package com.novapixelstudios.resolve.planner

import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Counts steps from how a phone moves while it is carried. The step counter that phones have built in needs a permission,
 * and this does not.
 *
 * A step is a short push. One push can be anything, so they only count once three of them came one after another in the
 * pace of someone who walks.
 */
class Walk {
    var steps = 0
        private set
    private var last = 0L
    private var weight = 0f
    private var push = 0f
    private var up = false
    private var pushedAt = 0L
    private var row = 0

    /** Takes one reading of the accelerometer, in m/s² at [ms], and gives the steps so far. */
    fun feel(ms: Long, x: Float, y: Float, z: Float): Int {
        val size = sqrt(x * x + y * y + z * z)
        if (last == 0L) {
            weight = size
            last = ms
            return steps
        }
        val dt = (ms - last).coerceIn(0, 200) / 1000f
        last = ms
        // What stays is the weight of the phone, whichever way it is held. What is left moves it.
        weight += (size - weight) * (1 - exp(-dt / .8f))
        push += (size - weight - push) * (1 - exp(-dt / .05f))
        if (!up && push > HARD) {
            up = true
            pushed(ms)
        } else if (up && push < SOFT) up = false
        return steps
    }

    private fun pushed(ms: Long) {
        val gap = ms - pushedAt
        if (gap < SHORTEST) return
        row = if (gap > LONGEST) 1 else row + 1
        pushedAt = ms
        steps += if (row < SURE) 0 else if (row == SURE) SURE else 1
    }

    companion object {
        /** How many steps end an alarm. */
        const val ENOUGH = 20
        private const val SURE = 3
        private const val HARD = .7f
        private const val SOFT = .15f
        private const val SHORTEST = 260L
        private const val LONGEST = 1300L
    }
}
