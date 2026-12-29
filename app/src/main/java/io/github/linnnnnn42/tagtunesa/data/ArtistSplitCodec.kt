package io.github.linnnnnn42.tagtunesa.data

import androidx.datastore.preferences.core.MutablePreferences
import io.github.linnnnnn42.tagtunesa.domain.ArtistSplit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * What the user said of how artist names are split, as JSON, in the settings and in backups:
 * `[{"name":"VISUAL ARTS / Key","artists":["VISUAL ARTS / Key"]}]`.
 */
internal object ArtistSplitCodec {
    /** Far more than anyone sets by hand; nothing else would keep a backup from bringing any number. */
    private const val MAX_SPLITS = 5_000
    private const val MAX_NAME = 1_000

    fun encode(splits: List<ArtistSplit>): JSONArray =
        JSONArray(splits.map { JSONObject().put("name", it.name).put("artists", JSONArray(it.artists)) })

    fun decode(text: String?): List<ArtistSplit> = try {
        if (text == null) emptyList() else decode(JSONArray(text))
    } catch (_: JSONException) {
        emptyList()
    }

    /** Leaves out what isn't one. */
    fun decode(json: JSONArray): List<ArtistSplit> = List(minOf(json.length(), MAX_SPLITS)) { json.opt(it) as? JSONObject }.mapNotNull { split ->
        val name = (split?.opt("name") as? String)?.trim().orEmpty()
        val listed = split?.opt("artists") as? JSONArray ?: return@mapNotNull null
        val artists = List(listed.length()) { listed.opt(it) as? String }
        if (name.isEmpty() || name.length > MAX_NAME || artists.isEmpty() || artists.any { it.isNullOrBlank() }) return@mapNotNull null
        ArtistSplit(name, artists.filterNotNull())
    }
}

internal fun MutablePreferences.setArtistSplits(splits: List<ArtistSplit>) {
    this[SettingsRepository.Keys.artistSplits] = ArtistSplitCodec.encode(splits).toString()
}
