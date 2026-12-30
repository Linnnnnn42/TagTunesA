package io.github.linnnnnn42.tagtunesa.domain

/** How many of the songs at hand have a tag. */
enum class TagShare {
    None, Some, All;

    companion object {
        fun of(count: Int, total: Int): TagShare = when {
            count <= 0 -> None
            count < total -> Some
            else -> All
        }
    }
}

/**
 * Changing one tag on several songs, some of which may have it. A change is true to put it on all of them, false to
 * take it off all, and null to leave each song as it is.
 */
object TagChanges {
    /** What a tag that [share] of the songs have comes to with [change]. */
    fun shown(share: TagShare, change: Boolean?): TagShare = when (change) {
        null -> share
        true -> TagShare.All
        false -> TagShare.None
    }

    /** What a tap makes of [change]: on all, off all, and back to how it was, without those that change nothing. */
    fun next(share: TagShare, change: Boolean?): Boolean? {
        val steps = when (share) {
            TagShare.None -> listOf(null, true)
            TagShare.Some -> listOf(null, true, false)
            TagShare.All -> listOf(null, false)
        }
        // One that is none of them (the songs have changed since) goes back to how it is.
        return steps[(steps.indexOf(change) + 1) % steps.size]
    }
}
