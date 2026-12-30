package io.github.linnnnnn42.tagtunesa.data

import io.github.linnnnnn42.tagtunesa.domain.NotSameArtists
import org.json.JSONArray
import org.json.JSONException

/** The artists the user said needn't be suggested as one, as JSON, in the settings and in backups: `[["Ann","Ann (Band)"]]`. */
internal object NotSameArtistsCodec {
    // Far more than anyone comes to by hand, as in `ArtistSplitCodec`.
    private const val MAX_MARKS = 5_000
    private const val MAX_NAMES = 200
    private const val MAX_NAME = 1_000

    fun encode(marks: Collection<NotSameArtists>): JSONArray = JSONArray(marks.map { JSONArray(it.names) })

    fun decode(text: String?): Set<NotSameArtists> = try {
        if (text == null) emptySet() else decode(JSONArray(text))
    } catch (_: JSONException) {
        emptySet()
    }

    /** Leaves out what isn't one. */
    fun decode(json: JSONArray): Set<NotSameArtists> =
        List(minOf(json.length(), MAX_MARKS)) { json.opt(it) as? JSONArray }.mapNotNullTo(LinkedHashSet()) { listed ->
            if (listed == null || listed.length() !in 2..MAX_NAMES) return@mapNotNullTo null
            val names = List(listed.length()) { listed.opt(it) as? String }
            if (names.any { it.isNullOrBlank() || it.length > MAX_NAME }) null else NotSameArtists(names.filterNotNullTo(LinkedHashSet()))
        }
}
