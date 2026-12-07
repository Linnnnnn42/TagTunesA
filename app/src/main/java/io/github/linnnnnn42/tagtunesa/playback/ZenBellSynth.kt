package io.github.linnnnnn42.tagtunesa.playback

import io.github.linnnnnn42.tagtunesa.domain.ZenBellKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Zen mode's two built-in bells, made in code (no audio files): sums of a bell's partials, each
 * dying away at its own pace, as 16-bit mono PCM.
 *
 * - The start bell is bright and clear: two quick strikes going up, a fifth apart.
 * - The end bell is soft: one low, slow strike like a singing bowl, two close tones beating gently.
 */
object ZenBellSynth {
    const val SAMPLE_RATE = 44_100

    /** A partial of a strike: a frequency ratio to the strike's pitch, its loudness and how long it rings. */
    private class Partial(val ratio: Double, val gain: Double, val decaySeconds: Double)

    private class Strike(
        val atSeconds: Double,
        val pitch: Double,
        val gain: Double,
        val attackSeconds: Double,
        val partials: List<Partial>,
        /** A second tone this many Hz above each partial, for a slow beating; 0 for none. */
        val beatHz: Double = 0.0,
    )

    // Partials of a small struck bell: a bright, clear ring.
    private val clearBell = listOf(
        Partial(1.0, 1.0, 1.2),
        Partial(2.0, 0.45, 0.8),
        Partial(3.0, 0.22, 0.5),
        Partial(4.16, 0.12, 0.35),
        Partial(5.43, 0.06, 0.25),
    )

    // Partials of a singing bowl: a soft, round ring that lasts.
    private val softBowl = listOf(
        Partial(1.0, 1.0, 2.2),
        Partial(2.71, 0.22, 1.2),
        Partial(5.15, 0.04, 0.6),
    )

    private fun strikes(kind: ZenBellKind): List<Strike> = when (kind) {
        ZenBellKind.Start -> listOf(
            Strike(0.0, pitch = 783.99, gain = 0.8, attackSeconds = 0.003, partials = clearBell), // G5
            Strike(0.32, pitch = 1174.66, gain = 1.0, attackSeconds = 0.003, partials = clearBell), // D6
        )
        ZenBellKind.End -> listOf(
            Strike(0.0, pitch = 392.0, gain = 1.0, attackSeconds = 0.025, partials = softBowl, beatHz = 1.3), // G4
        )
    }

    fun durationSeconds(kind: ZenBellKind): Double = when (kind) {
        ZenBellKind.Start -> 2.8
        ZenBellKind.End -> 4.5
    }

    /** The bell as samples at [SAMPLE_RATE], loud but not clipping, and silent at the very end. */
    fun render(kind: ZenBellKind): ShortArray {
        val count = (durationSeconds(kind) * SAMPLE_RATE).roundToInt()
        val mix = DoubleArray(count)
        for (strike in strikes(kind)) {
            val start = (strike.atSeconds * SAMPLE_RATE).roundToInt()
            for (i in start until count) {
                val t = (i - start).toDouble() / SAMPLE_RATE
                val attack = min(1.0, t / strike.attackSeconds)
                var sample = 0.0
                for (p in strike.partials) {
                    val f = strike.pitch * p.ratio
                    val envelope = p.gain * exp(-t / p.decaySeconds)
                    sample += envelope * sin(2 * PI * f * t)
                    if (strike.beatHz > 0) sample += envelope * 0.6 * sin(2 * PI * (f + strike.beatHz) * t)
                }
                mix[i] += strike.gain * attack * sample
            }
        }
        // The last 80 ms fade to nothing, so the bell never ends with a click.
        val tail = (0.08 * SAMPLE_RATE).toInt()
        for (i in 0 until tail) mix[count - 1 - i] *= i.toDouble() / tail
        val peak = mix.maxOf { abs(it) }.takeIf { it > 0 } ?: 1.0
        val scale = PEAK * Short.MAX_VALUE / peak
        return ShortArray(count) { (mix[it] * scale).roundToInt().toShort() }
    }

    private const val PEAK = 0.7
}
