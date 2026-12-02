package be.jellepauwels.wtracker.trackfilter

/**
 * All thresholds of the GPS filters in one place (README "Bescherming tegen foute GPS-punten
 * en voertuigen"). Later adjustable in the settings.
 */
data class FilterConfig(
    /** Start counting once a point is at least this accurate (m). */
    val startAccuracyM: Float = 20f,
    /** Points less accurate than this are ignored (m). */
    val maxAccuracyM: Float = 25f,
    /** Apparent speed above this = jump / outlier (km/h). */
    val jumpSpeedKmh: Double = 10.0,
    /** No good point for this long = signal lost (ms). */
    val gapMs: Long = 15_000,
    /** Good points in a row needed after a signal loss. */
    val recoveryPoints: Int = 3,
    /** The piece across a signal loss counts as "estimated" up to this speed (km/h). */
    val bridgeSpeedKmh: Double = 7.0,
    /**
     * GPS wander (standing still) and noise: a step only counts once the point is further from
     * the last counted point than this many times its accuracy ...
     */
    val stepAccuracyFactor: Float = 1.5f,
    /** ... and at least this far (m). */
    val minStepM: Float = 5f,
    /** Vehicle: faster than this ... (km/h) */
    val vehicleSpeedKmh: Double = 12.0,
    /** ... for longer than this (ms). */
    val vehicleMinMs: Long = 30_000,
    /** Back to walking pace: slower than this ... (km/h) */
    val walkingSpeedKmh: Double = 7.0,
    /** ... for this long (ms). */
    val walkingAgainMs: Long = 60_000,
)
