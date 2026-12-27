package io.github.linnnnnn42.tagtunesa.data.library

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.linnnnnn42.tagtunesa.data.db.SongStamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Which of the songs MediaStore didn't list go, stay or have a new id. */
@RunWith(AndroidJUnit4::class) // for Uri only
class MissingSongsTest {
    private class Storage(
        val files: Set<String> = emptySet(),
        val unreadable: Set<String> = emptySet(),
        val mounted: Set<String> = setOf(INTERNAL, CARD),
        val noMedia: Set<String> = emptySet(),
        val notMusic: Set<Long>? = emptySet(),
    ) : StorageCheck {
        val lookedAt = mutableListOf<String>()

        override fun fileAt(path: String): FileState {
            lookedAt += path
            return when (path) {
                in unreadable -> FileState.Unknown
                in files -> FileState.There
                else -> FileState.Gone
            }
        }

        override fun isMounted(volume: String) = volume in mounted
        override fun hasNoMedia(folder: String) = folder in noMedia
        override fun notMusic(ids: Collection<Long>) = notMusic?.intersect(ids.toSet())
    }

    private fun stamp(id: Long, path: String, size: Long = id, modified: Long = id) =
        SongStamp(id, modified, size, path, inMusicDir = true, coverPath = null)

    private fun file(id: Long, path: String, size: Long = id, modified: Long = id) = AudioFile(
        id = id, uri = Uri.parse("content://media/$id"), path = path, filename = path.substringAfterLast('/'),
        inMusicDir = true, title = null, artist = null, album = null, albumId = null, durationMs = 0,
        dateModified = modified, dateAdded = 0, size = size,
    )

    private data class Sorted(val newIds: Map<Long, Long>, val gone: Set<Long>, val kept: Set<Long>)

    private fun sort(stamps: List<SongStamp>, listed: List<AudioFile>, storage: Storage): Sorted? =
        MissingSongs.sort(stamps, listed, storage)?.let { Sorted(it.renumbered.mapValues { (_, f) -> f.id }, it.gone, it.kept) }

    private val a = "$INTERNAL/Music/a.mp3"
    private val b = "$INTERNAL/Music/b.mp3"
    private val c = "$CARD/Music/c.mp3"

    @Test
    fun `an ordinary scan looks at no files`() {
        val storage = Storage(notMusic = null)
        assertEquals(Sorted(emptyMap(), emptySet(), emptySet()), sort(listOf(stamp(1, a)), listOf(file(1, a), file(2, b)), storage))
        assertEquals(emptyList<String>(), storage.lookedAt)

        sort(listOf(stamp(1, a), stamp(2, b)), listOf(file(1, a)), storage)
        assertEquals("only the missing one", listOf(b), storage.lookedAt)
    }

    @Test
    fun `songs of a volume that isn't mounted stay`() {
        val all = listOf(stamp(1, a), stamp(2, b), stamp(3, c))
        assertEquals(
            "the card is out, and b was deleted",
            Sorted(emptyMap(), gone = setOf(2), kept = setOf(3)),
            sort(all, listOf(file(1, a)), Storage(files = setOf(a), mounted = setOf(INTERNAL))),
        )
        assertEquals(
            "nothing is mounted yet",
            Sorted(emptyMap(), gone = emptySet(), kept = setOf(1, 2, 3)),
            sort(all, emptyList(), Storage(mounted = emptySet())),
        )
        assertEquals(
            "mounted, but MediaStore is behind",
            Sorted(emptyMap(), gone = emptySet(), kept = setOf(3)),
            sort(all, listOf(file(1, a), file(2, b)), Storage(files = setOf(a, b, c))),
        )
    }

    @Test
    fun `no songs at all is believed only for files that are gone`() {
        val all = listOf(stamp(1, a), stamp(2, b))
        assertEquals(Sorted(emptyMap(), gone = emptySet(), kept = setOf(1, 2)), sort(all, emptyList(), Storage(files = setOf(a, b))))
        assertEquals(Sorted(emptyMap(), gone = setOf(1, 2), kept = emptySet()), sort(all, emptyList(), Storage()))
        assertEquals(
            "the storage doesn't tell",
            Sorted(emptyMap(), gone = emptySet(), kept = setOf(1, 2)),
            sort(all, emptyList(), Storage(unreadable = setOf(a, b))),
        )
    }

    @Test
    fun `hidden songs go though their files are there`() {
        val deep = "$INTERNAL/Music/x/y/d.mp3"
        val beside = "$INTERNAL/Music/xy/e.mp3"
        val all = listOf(stamp(1, a), stamp(2, deep), stamp(3, beside))
        val files = setOf(a, deep, beside)
        fun with(noMedia: String) = sort(all, emptyList(), Storage(files = files, noMedia = setOf(noMedia)))

        assertEquals(Sorted(emptyMap(), gone = setOf(2), kept = setOf(1, 3)), with("$INTERNAL/Music/x/y"))
        assertEquals(Sorted(emptyMap(), gone = setOf(2), kept = setOf(1, 3)), with("$INTERNAL/Music/x"))
        assertEquals("Android doesn't heed one there", Sorted(emptyMap(), gone = emptySet(), kept = setOf(1, 2, 3)), with(INTERNAL))
    }

    @Test
    fun `which folders a nomedia file hides`() {
        fun hides(folder: String, sdk: Int) = MissingSongs.canBeHidden(folder, INTERNAL, sdk)
        assertFalse(hides(INTERNAL, 28))
        assertFalse(hides(INTERNAL, 36))
        assertTrue(hides("$INTERNAL/Music", 30))
        assertFalse(hides("$INTERNAL/Music", 31))
        assertFalse(hides("$INTERNAL/download", 31))
        assertTrue(hides("$INTERNAL/Songs", 31))
        assertTrue(hides("$INTERNAL/Music/Music", 31))
    }

    @Test
    fun `songs that no longer count as music go`() {
        val all = listOf(stamp(1, a), stamp(2, b))
        assertEquals(
            Sorted(emptyMap(), gone = setOf(1), kept = setOf(2)),
            sort(all, emptyList(), Storage(files = setOf(a, b), notMusic = setOf(1))),
        )
        assertEquals(
            "MediaStore still has the old id, so the new one is another song",
            Sorted(emptyMap(), gone = setOf(1), kept = emptySet()),
            sort(listOf(stamp(1, a)), listOf(file(9, a)), Storage(files = setOf(a), notMusic = setOf(1))),
        )
        assertNull("no answer", sort(all, emptyList(), Storage(files = setOf(a, b), notMusic = null)))
    }

    @Test
    fun `a file under a new id is matched by its path, whatever its capitals`() {
        assertEquals(
            Sorted(mapOf(1L to 11L), gone = emptySet(), kept = setOf(2)),
            sort(
                listOf(stamp(1, a), stamp(2, b)),
                listOf(file(11, "$INTERNAL/music/A.mp3"), file(12, c)),
                Storage(files = setOf(a, b, c)),
            ),
        )
        assertEquals(
            "a song without a path matches nothing",
            Sorted(emptyMap(), gone = setOf(1), kept = emptySet()),
            sort(listOf(stamp(1, "")), listOf(file(11, "")), Storage()),
        )
    }

    @Test
    fun `another song renamed to the path of a deleted one keeps to itself`() {
        assertEquals(
            Sorted(emptyMap(), gone = setOf(1), kept = emptySet()),
            sort(listOf(stamp(1, a), stamp(2, b)), listOf(file(2, a)), Storage(files = setOf(a))),
        )
        assertEquals(
            "edited too",
            Sorted(emptyMap(), gone = setOf(1), kept = emptySet()),
            sort(listOf(stamp(1, a), stamp(2, b)), listOf(file(2, a, size = 77, modified = 99)), Storage(files = setOf(a))),
        )
        assertEquals(
            "one file with two rows is one song",
            Sorted(mapOf(1L to 2L), gone = emptySet(), kept = emptySet()),
            sort(listOf(stamp(1, a), stamp(2, a)), listOf(file(2, a)), Storage(files = setOf(a))),
        )
    }

    @Test
    fun `everything at once`() {
        val trashed = "$INTERNAL/Music/t.mp3"
        val hidden = "$INTERNAL/Voice/h.mp3"
        val unlisted = "$INTERNAL/Music/k.mp3"
        assertEquals(
            Sorted(mapOf(2L to 20L), gone = setOf(4, 5), kept = setOf(3, 6)),
            sort(
                listOf(stamp(1, a), stamp(2, b), stamp(3, c), stamp(4, trashed), stamp(5, hidden), stamp(6, unlisted)),
                listOf(file(1, a), file(20, b), file(30, "$INTERNAL/Music/new.mp3")),
                Storage(
                    // The trash renames a file.
                    files = setOf(a, b, "$INTERNAL/Music/.trashed-1800000000-t.mp3", hidden, unlisted),
                    mounted = setOf(INTERNAL),
                    noMedia = setOf("$INTERNAL/Voice"),
                ),
            ),
        )
    }

    private companion object {
        const val INTERNAL = "/storage/emulated/0"
        const val CARD = "/storage/1234-ABCD"
    }
}
