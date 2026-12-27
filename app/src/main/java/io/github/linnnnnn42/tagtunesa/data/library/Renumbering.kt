package io.github.linnnnnn42.tagtunesa.data.library

/**
 * Songs that get new ids (old id -> new id), all at once: a new id may be the old one of another
 * song that gets a new one too.
 *
 * The database takes them in one transaction, but what is stored about songs outside it can't be
 * part of that. So this is written down first, and that only follows once the database has the new
 * ids. After a crash in between, [witness], one of the songs by its old id, tells whether it does:
 * without the new ids, that id still has the song with the path [witnessPath].
 */
data class Renumbering(val newIds: Map<Long, Long>, val witness: Long, val witnessPath: String) {
    private val given = newIds.values.toHashSet()

    /**
     * The id [id] stands for now. Null when it was that of a song long gone: another song has it
     * now, to which nothing that was stored applies.
     */
    fun newId(id: Long): Long? = newIds[id] ?: id.takeIf { it !in given }
}
