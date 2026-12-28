package io.github.linnnnnn42.tagtunesa.data.ai

import io.github.linnnnnn42.tagtunesa.data.AiField
import io.github.linnnnnn42.tagtunesa.data.db.Song
import io.github.linnnnnn42.tagtunesa.domain.LibraryOp

/** A song going into a request, with the only [fields] of it that may be sent; see [SongDisclosure.outgoing]. */
data class AiOutgoingSong(val description: AiSongDescription, val fields: Set<AiField>)

/**
 * What the AI may be told about each song: the one place that decides it, for every request.
 * [AiTagHelper] gets a fresh one right before anything is sent, so a song hidden while a run is
 * going on is left out of the rest of it.
 *
 * A song that carries the app's tag "Hidden from Tagi" ([isHidden]) is sent with those of the fields
 * a task sends that are in [hiddenFields] as well. When that leaves none, it isn't sent at all.
 * Nor is one that isn't there any more, or not under its id ([isHidden] gives null): nobody can
 * tell whether it is hidden.
 */
class SongDisclosure(private val hiddenFields: Set<AiField>, private val isHidden: (Long) -> Boolean?) {
    /** What may be sent about a song by a task that sends the [usual] fields. */
    fun fields(songId: Long, usual: Set<AiField>): Set<AiField> = when (isHidden(songId)) {
        null -> emptySet()
        true -> usual intersect hiddenFields
        false -> usual
    }

    /** Whether a task that sends the [usual] fields leaves a song out because it is hidden. */
    fun skips(songId: Long, usual: Set<AiField>): Boolean = isHidden(songId) == true && fields(songId, usual).isEmpty()

    /** Whether a task that sends the [usual] fields leaves a song out, hidden or gone. */
    private fun leavesOut(songId: Long, usual: Set<AiField>): Boolean = isHidden(songId) == null || skips(songId, usual)

    /** Those of [songs] that may be sent, each with what may be. */
    fun outgoing(songs: List<AiSongDescription>, usual: Set<AiField>): List<AiOutgoingSong> =
        songs.filterNot { leavesOut(it.song.id, usual) }.map { AiOutgoingSong(it, fields(it.song.id, usual)) }

    /**
     * [song] with no more than may be told when it is named as an example of a tag, by title and
     * artist whatever the settings say for other songs. Null when its title may not be told.
     */
    fun example(song: Song): Song? {
        val fields = fields(song.id, EXAMPLE_FIELDS)
        return when {
            AiField.Title !in fields -> null
            AiField.Artist !in fields -> song.copy(artist = null, artists = null)
            else -> song
        }
    }

    /**
     * Earlier operations as they may be sent back to the AI: a split names songs by their ids, and
     * one that has been hidden since goes from there too.
     */
    fun operations(ops: List<LibraryOp>, usual: Set<AiField>): List<LibraryOp> = ops.map { op ->
        if (op !is LibraryOp.Split) return@map op
        op.copy(parts = op.parts.map { part -> part.copy(songs = part.songs.filterNot { leavesOut(it, usual) }) })
    }

    companion object {
        /** What an example of a tag's songs shows. */
        val EXAMPLE_FIELDS = setOf(AiField.Title, AiField.Artist)
    }
}
