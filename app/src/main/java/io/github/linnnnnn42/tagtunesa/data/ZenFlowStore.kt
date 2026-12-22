package io.github.linnnnnn42.tagtunesa.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.linnnnnn42.tagtunesa.domain.ZenBell
import io.github.linnnnnn42.tagtunesa.domain.ZenDurations
import io.github.linnnnnn42.tagtunesa.domain.ZenFlow
import io.github.linnnnnn42.tagtunesa.domain.ZenPhaseKind
import io.github.linnnnnn42.tagtunesa.domain.ZenRounds
import io.github.linnnnnn42.tagtunesa.domain.ZenStage

private val flowKey = stringPreferencesKey("zen_flow")

/**
 * Zen mode's flow in the settings, as last left: the setup from before flows when none was kept yet,
 * and the default one when what was kept can't be read.
 */
internal fun Preferences.zenFlow(): ZenFlow {
    val kept = this[flowKey] ?: return classicZenFlow()
    return ZenFlowCodec.decode(kept) ?: ZenFlow()
}

/** Keeps [flow]. The setup from before flows stays as it was, for an older version put back. */
internal fun MutablePreferences.setZenFlow(flow: ZenFlow) {
    this[flowKey] = ZenFlowCodec.encode(flow)
}

/**
 * The setup from before flows, each part of it under keys of its own: one focus and one break, a
 * bell before each, and a number of rounds. What was never set is as it is by default.
 */
private fun Preferences.classicZenFlow(): ZenFlow {
    fun stage(name: String, kind: ZenPhaseKind) = ZenStage(
        minutes = ZenDurations.clamp(this[intPreferencesKey("zen_${name}_minutes")] ?: ZenDurations.default(kind)),
        music = this[booleanPreferencesKey("zen_${name}_music")] ?: true,
        presetId = this[longPreferencesKey("zen_${name}_preset")],
    )
    fun bell(name: String) = ZenBell(
        enabled = this[booleanPreferencesKey("zen_${name}_bell_on")] ?: true,
        soundUri = this[stringPreferencesKey("zen_${name}_bell_uri")],
        soundName = this[stringPreferencesKey("zen_${name}_bell_name")],
    )
    return ZenFlow.classic(
        startBell = bell("start"),
        focus = stage("focus", ZenPhaseKind.Focus),
        endBell = bell("end"),
        rest = stage("rest", ZenPhaseKind.Rest),
        repeats = when (val rounds = this[intPreferencesKey("zen_rounds")]) {
            null -> ZenRounds.DEFAULT
            // No limit.
            0 -> null
            else -> rounds.coerceIn(ZenRounds.MIN, ZenRounds.MAX)
        },
    )
}
