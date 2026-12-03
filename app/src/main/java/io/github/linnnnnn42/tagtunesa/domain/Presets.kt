package io.github.linnnnnn42.tagtunesa.domain

import io.github.linnnnnn42.tagtunesa.data.db.PresetTag
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The rules of presets: which tags they include, require or exclude (see [TagFilter]). */
object PresetRules {
    /** A preset name must be strictly shorter than this many characters. */
    const val NAME_LIMIT = 40

    /** Checks a preset name like a tag name, except that emoji are welcome. */
    fun validateName(name: String, existing: Collection<String>, renamingFrom: String? = null): TagNameError? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return TagNameError.Empty
        if (trimmed.codePointCount(0, trimmed.length) >= NAME_LIMIT) return TagNameError.TooLong(NAME_LIMIT)
        val clash = existing.any {
            it.equals(trimmed, ignoreCase = true) && !it.equals(renamingFrom, ignoreCase = true)
        }
        return if (clash) TagNameError.AlreadyExists else null
    }

    /** The rule of a filter: its tags that aren't neutral. */
    fun ruleOf(states: Map<Long, TagFilterState>): Map<Long, TagFilterState> =
        states.filterValues { it != TagFilterState.Neutral }

    /**
     * The states a removed tag hands to the tags it was split into. Including or excluding the
     * tag means including or excluding all of its parts; requiring it can't be put in parts
     * (a song needs only one of them), so it carries over only to a single part.
     */
    fun splitInto(presetTags: List<PresetTag>, partIds: List<Long>): List<PresetTag> =
        presetTags.flatMap { rule ->
            val state = TagFilterState.fromCode(rule.state)
            if (state == TagFilterState.Require && partIds.size != 1) emptyList()
            else partIds.map { PresetTag(rule.presetId, it, rule.state) }
        }
}

/**
 * The "A to Z" bar beside the presets: a star for the pinned ones, a `#` for names that don't
 * start with a letter (digits, symbols, kana...), then A to Z, which Chinese names join by the
 * pinyin of their first character.
 */
object PresetIndex {
    const val PINNED = "☆"
    const val OTHER = "#"
    val LETTERS: List<String> = listOf(PINNED, OTHER) + ('A'..'Z').map { it.toString() }

    /** Position of [letter] in [LETTERS]; anything else goes under [OTHER]. */
    fun rank(letter: String): Int = LETTERS.indexOf(letter).takeIf { it >= 0 } ?: LETTERS.indexOf(OTHER)

    /**
     * The page to show for [letter], given the letters of the presets in page order: the first
     * preset under it, else the next one after it, else the last one.
     */
    fun pageFor(letter: String, pageLetters: List<String>): Int? {
        if (pageLetters.isEmpty()) return null
        val wanted = rank(letter)
        val index = pageLetters.indexOfFirst { rank(it) >= wanted }
        return if (index >= 0) index else pageLetters.lastIndex
    }
}

/**
 * Where a cover of a preset's stack is as the stack scatters. At rest the covers lie on top of
 * each other, each a little turned. As the preset leaves, they fly off upward, each in its own
 * direction within a cone of [CONE_DEGREES] around straight up, the top one first; a preset
 * coming in has its covers fly in along the mirror image of that, from below, the top one last.
 */
object CoverScatter {
    const val CONE_DEGREES = 120f

    /** How much later than the cover above it each cover starts to move, as a share of the way. */
    private const val STAGGER = 0.12f

    data class Pose(
        /** Offset from the resting place, as a share of the distance the covers fly. */
        val x: Float,
        val y: Float,
        /** Clockwise, in degrees. */
        val rotation: Float,
        val alpha: Float,
    )

    /**
     * The pose of cover [index] (0 = top) of [count] when the stack is [progress] of the way out:
     * 0 at rest, up to 1 when it is gone upward, down to -1 when it is gone downward (it comes in
     * from below, or leaves that way when going back). [seed] picks each cover's direction and
     * turn, so they stay put while the preset is shown.
     */
    fun pose(index: Int, count: Int, progress: Float, seed: Long): Pose {
        val rest = restRotation(index, seed)
        val out = progress.coerceIn(-1f, 1f)
        if (out == 0f) return Pose(0f, 0f, rest, 1f)
        // The top cover moves first on the way out, so it lands last on the way in.
        val delay = STAGGER * index
        val span = 1f - STAGGER * (count - 1).coerceAtLeast(0)
        val t = ((abs(out) - delay) / span).coerceIn(0f, 1f)
        val eased = t * t * (3 - 2 * t)
        val angle = directionDegrees(index, count, seed)
        val radians = angle / 180f * PI.toFloat()
        // Up is negative y on screen; going down mirrors the path across the horizontal axis.
        val up = if (out > 0) 1f else -1f
        val x = sin(radians) * eased
        val y = -cos(radians) * eased * up
        val spin = turnDegrees(index, seed) * eased * up
        return Pose(x, y, rest + spin, 1f - eased * eased)
    }

    /**
     * The direction a cover flies in, in degrees from straight up (negative to the left), spread
     * over the cone: the covers take evenly spaced lanes, shuffled by [seed], each nudged a bit.
     */
    fun directionDegrees(index: Int, count: Int, seed: Long): Float {
        val half = CONE_DEGREES / 2
        if (count <= 1) return (unit(seed, index, 1) * 2 - 1) * half * 0.3f
        val lanes = (0 until count).sortedBy { unit(seed, it, 2) }
        val lane = lanes.indexOf(index)
        val width = CONE_DEGREES / count
        val center = -half + width * (lane + 0.5f)
        return center + (unit(seed, index, 3) - 0.5f) * width * 0.6f
    }

    /** How a cover lies at rest: the top one nearly straight, the ones below more turned. */
    fun restRotation(index: Int, seed: Long): Float {
        val spread = if (index == 0) 3f else 5f + 3f * index
        return (unit(seed, index, 4) * 2 - 1) * spread
    }

    /** How much a cover turns on its way out, either way. */
    private fun turnDegrees(index: Int, seed: Long): Float {
        val amount = 25f + 30f * unit(seed, index, 5)
        return if (unit(seed, index, 6) < 0.5f) -amount else amount
    }

    /** A number in [0, 1) for one cover and purpose, steady for a [seed] (SplitMix64 finalizer). */
    private fun unit(seed: Long, index: Int, purpose: Int): Float {
        var z = seed xor (index * -0x61c8864680b583ebL) xor (purpose * -0x40a7b892e31b1a47L)
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        z = z xor (z ushr 31)
        return (z ushr 40).toFloat() / (1L shl 24).toFloat()
    }
}
