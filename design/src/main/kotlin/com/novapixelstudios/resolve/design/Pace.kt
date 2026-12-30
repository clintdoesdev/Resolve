package com.novapixelstudios.resolve.design

/**
 * Watches whether a phone keeps up with the glass while it moves. One slow frame means nothing, and neither does the
 * first second, when everything is loaded for the first time. A row of slow ones does.
 */
internal class Pace {
    private val frames = LongArray(24)
    private var count = 0
    private var warm = 0L

    /** Takes how long the last frame was, in nanoseconds. True when the phone is too slow. */
    fun tooSlow(frame: Long): Boolean {
        if (warm < SECOND) {
            warm += frame
            return false
        }
        frames[count++ % frames.size] = frame
        // Nobody should wait for 24 of these.
        if (crawls) return true
        return count >= frames.size && frames.sorted()[frames.size / 2] > SECOND / 28
    }

    /** True for a phone that nearly stands still: seven pictures a second, or less. */
    val crawls: Boolean get() = count >= STUCK_FOR && (1..STUCK_FOR).all { frames[(count - it) % frames.size] > SECOND / 7 }

    private companion object {
        const val SECOND = 1_000_000_000L
        const val STUCK_FOR = 6
    }
}
