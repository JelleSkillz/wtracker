package be.jellepauwels.wtracker.map

import kotlin.math.abs
import kotlin.math.min

/** Helpers for compass angles in degrees (0 = north, clockwise). */
object Angles {
    /** Shortest turn from [from] to [to], in -180..180 (so 359° -> 1° is +2°, not -358°). */
    fun delta(from: Float, to: Float): Float {
        val d = ((to - from) % 360f + 540f) % 360f - 180f
        return if (d == -180f) 180f else d
    }

    fun normalize(angle: Float): Float = ((angle % 360f) + 360f) % 360f

    /**
     * Moves [from] towards [to]. Small changes use [slow] (calm, no shivering), big turns
     * up to [fast] (quick to follow when you turn around).
     */
    fun approach(from: Float, to: Float, slow: Float, fast: Float): Float {
        val d = delta(from, to)
        val factor = slow + (fast - slow) * min(1f, abs(d) / BIG_TURN_DEGREES)
        return normalize(from + factor * d)
    }

    private const val BIG_TURN_DEGREES = 60f
}
