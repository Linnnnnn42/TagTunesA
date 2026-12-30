package io.github.linnnnnn42.tagtunesa.domain

/** Where the full player shows how far Zen mode is. */
enum class ZenRingPlace {
    /** At the top right. The default. */
    Corner,

    /** Around the hole in the screen for the camera, where the phone has one a ring fits around. */
    Camera,
}

/**
 * How the full player's Zen ring looks, in dp. What is said of the [ZenRingPlace.Camera] is relative to the hole
 * and to the ring that fits it, so all zeros are the automatic result. The values are as the user left them: they are
 * limited to what the screen has room for when the ring is drawn.
 */
data class ZenRingStyle(
    val place: ZenRingPlace = ZenRingPlace.Corner,
    val stroke: Float = STROKE,
    /** The ring's outer diameter in the corner. */
    val cornerSize: Float = CORNER_SIZE,
    /** Around the camera: how much larger the outer diameter is than the automatic one. */
    val growth: Float = 0f,
    /** How far its middle is from the hole's, to the right and down, with the phone held the way it was made for. */
    val right: Float = 0f,
    val down: Float = 0f,
) {
    /** Whether it is around the camera just as the hole was found; the thickness is a matter of taste. */
    val isAligned: Boolean get() = growth == 0f && right == 0f && down == 0f

    fun aligned() = copy(growth = 0f, right = 0f, down = 0f)

    /** Whether it looks in the corner as it does by default. */
    val isDefaultInCorner: Boolean get() = cornerSize == CORNER_SIZE && stroke == STROKE

    /** As by default in the corner; what is said of the camera stays. */
    fun defaultInCorner() = copy(cornerSize = CORNER_SIZE, stroke = STROKE)

    companion object {
        const val STROKE = 2f
        const val CORNER_SIZE = 18f
        val CORNER_SIZES = 12f..28f
        val STROKES = 1f..4f
    }
}
