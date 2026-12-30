package io.github.linnnnnn42.tagtunesa.data

import io.github.linnnnnn42.tagtunesa.domain.NotSameArtists
import org.json.JSONArray
import org.json.JSONException

/** The artists the user said needn't be suggested as one, as JSON, in the settings and in backups: `[["Ann","Ann (Band)"]]`. */
internal object NotSameArtistsCodec {
    /** Far more groups than anyone comes to by hand, and few enough to compare each with each. */
    private const val MAX_FROM_BACKUP = 1_000

    /** All names of a backup's groups together, in characters, and [NAME_COST] for each name. */
    private const val MAX_TEXT_FROM_BACKUP = 400_000
    private const val NAME_COST = 20

    fun encode(marks: Collection<NotSameArtists>): JSONArray = JSONArray(marks.map { JSONArray(it.names) })

    /** Those in the settings: all of them, as the user said so. */
    fun decode(text: String?): Set<NotSameArtists> = try {
        if (text == null) emptySet() else JSONArray(text).let { json -> List(json.length()) { read(json.opt(it)) }.filterNotNullTo(LinkedHashSet()) }
    } catch (_: JSONException) {
        emptySet()
    }

    /** Those of a backup, which can come from anywhere: only as many as are quick to go through. */
    fun fromBackup(json: JSONArray): List<NotSameArtists> {
        var left = MAX_TEXT_FROM_BACKUP
        val marks = ArrayList<NotSameArtists>()
        for (i in 0 until minOf(json.length(), MAX_FROM_BACKUP)) {
            val listed = json.opt(i) as? JSONArray ?: continue
            // Before anything is made of it.
            for (name in 0 until listed.length()) {
                left -= NAME_COST + ((listed.opt(name) as? String)?.length ?: 0)
                if (left < 0) return marks
            }
            read(listed)?.let(marks::add)
        }
        return marks
    }

    /** Null for what isn't one. */
    private fun read(listed: Any?): NotSameArtists? {
        if (listed !is JSONArray || listed.length() < 2) return null
        val names = List(listed.length()) { listed.opt(it) as? String }
        return if (names.any { it.isNullOrBlank() }) null else NotSameArtists(names.filterNotNullTo(LinkedHashSet()))
    }
}
