package io.github.linnnnnn42.tagtunesa.data

import io.github.linnnnnn42.tagtunesa.domain.ZenBell
import io.github.linnnnnn42.tagtunesa.domain.ZenBellBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenBellKind
import io.github.linnnnnn42.tagtunesa.domain.ZenBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenDurations
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenItem
import io.github.linnnnnn42.tagtunesa.domain.ZenLoop
import io.github.linnnnnn42.tagtunesa.domain.ZenLoops
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseBlock
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenRounds
import io.github.linnnnnn42.tagtunesa.domain.ZenStage
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Zen mode's flow as one stored value, JSON with the [VERSION] of its layout. Blocks aren't stored
 * with their ids: they are numbered in order as they are read.
 */
internal object ZenFlowCodec {
    private const val VERSION = 1

    fun encode(flow: ZenFlow): String = JSONObject()
        .put("version", VERSION)
        // 0 for no limit.
        .put("repeats", flow.repeats ?: 0)
        .put("items", JSONArray(flow.items.map(::itemToJson)))
        .toString()

    /** The flow [text] holds; null when it is damaged or in a layout this build doesn't know. */
    fun decode(text: String): ZenFlow? = try {
        val json = JSONObject(text)
        if (json.getInt("version") != VERSION) null else Reader().flow(json)
    } catch (_: JSONException) {
        null
    }

    private fun itemToJson(item: ZenItem): JSONObject = when (item) {
        is ZenPhaseBlock -> JSONObject()
            .put("type", if (item.kind == ZenPhaseKind.Focus) FOCUS else REST)
            .put("minutes", item.stage.minutes)
            .put("music", item.stage.music)
            // Left out when null.
            .putOpt("preset", item.stage.presetId)
        is ZenBellBlock -> JSONObject()
            .put("type", if (item.kind == ZenBellKind.Start) START_BELL else END_BELL)
            .put("on", item.bell.enabled)
            .putOpt("sound", item.bell.soundUri)
            .putOpt("name", item.bell.soundName)
        is ZenLoop -> JSONObject()
            .put("type", LOOP)
            .put("times", item.times)
            .put("blocks", JSONArray(item.blocks.map(::itemToJson)))
    }

    private class Reader {
        private var id = 0L

        fun flow(json: JSONObject): ZenFlow {
            val items = json.getJSONArray("items").objects().map { item ->
                if (item.getString("type") == LOOP) loop(item) else block(item)
            }
            val repeats = json.getInt("repeats")
            val flow = ZenFlow(items, if (repeats == 0) null else repeats.coerceIn(ZenRounds.MIN, ZenRounds.MAX))
            if (flow.blocks.size > ZenFlow.MAX_BLOCKS) throw JSONException("Too many blocks")
            return flow
        }

        private fun loop(json: JSONObject): ZenLoop {
            val id = ++id
            val blocks = json.getJSONArray("blocks").objects().map(::block)
            if (blocks.isEmpty()) throw JSONException("An empty loop")
            return ZenLoop(id, blocks, json.getInt("times").coerceIn(ZenLoops.MIN, ZenLoops.MAX))
        }

        private fun block(json: JSONObject): ZenBlock = when (val type = json.getString("type")) {
            FOCUS -> ZenPhaseBlock(++id, ZenPhaseKind.Focus, stage(json))
            REST -> ZenPhaseBlock(++id, ZenPhaseKind.Rest, stage(json))
            START_BELL -> ZenBellBlock(++id, ZenBellKind.Start, bell(json))
            END_BELL -> ZenBellBlock(++id, ZenBellKind.End, bell(json))
            else -> throw JSONException("Not a block: $type")
        }

        private fun stage(json: JSONObject) = ZenStage(
            minutes = ZenDurations.clamp(json.getInt("minutes")),
            music = json.getBoolean("music"),
            presetId = if (json.has("preset")) json.getLong("preset") else null,
        )

        private fun bell(json: JSONObject) = ZenBell(
            enabled = json.getBoolean("on"),
            soundUri = if (json.has("sound")) json.getString("sound") else null,
            soundName = if (json.has("name")) json.getString("name") else null,
        )

        private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
    }

    private const val FOCUS = "focus"
    private const val REST = "break"
    private const val START_BELL = "start_bell"
    private const val END_BELL = "end_bell"
    private const val LOOP = "loop"
}
